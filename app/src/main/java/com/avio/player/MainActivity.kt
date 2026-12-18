package com.avio.player

import com.avio.player.ui.frostedPanel
import com.avio.player.ui.glassSurface
import com.avio.player.ui.glassOutline
import dev.chrisbanes.haze.hazeSource
import com.avio.player.ui.enterOnChange
import com.avio.player.ui.popIn
import com.avio.player.ui.tr
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import com.avio.player.ui.glass
import com.avio.player.ui.neonFocus
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import com.avio.player.playback.MediaPlayback
import com.avio.player.playback.PlaybackItem
import com.avio.player.data.XtreamMediaType
import com.avio.player.data.XtreamPlaybackUrlBuilder
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.FavoritesRepository
import com.avio.player.data.FavoriteItem
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.PlaylistRepository
import com.avio.player.data.M3uDownloadClient
import com.avio.player.data.PlaylistEntry
import com.avio.player.data.XtreamApi
import com.avio.player.data.XtreamStream
import com.avio.player.data.EpgDownloadClient
import com.avio.player.data.XmlTvGuide
import com.avio.player.ui.live.LiveTvScreen
import com.avio.player.ui.live.LiveTvState
import com.avio.player.ui.vod.VodScreen
import com.avio.player.ui.vod.VodState
import com.avio.player.data.VodKind
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl

private val Bg: Color get() = com.avio.player.ui.Az.Bg
private val SurfaceAz: Color get() = com.avio.player.ui.Az.Glass
private val Elevated: Color get() = com.avio.player.ui.Az.Elevated
private val Cyan: Color get() = com.avio.player.ui.Az.Cyan
private val Violet: Color get() = com.avio.player.ui.Az.Violet
private val Muted: Color get() = com.avio.player.ui.Az.Muted

class MainActivity : ComponentActivity() {
    /**
     * Home while a player is open: phones continue in a small picture-in-picture
     * window; on TVs the app goes to the background and playback stops.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android TV / Google TV / Fire TV: never a mini player. Stop audio immediately;
        // onStop repeats that in case this hint is skipped.
        if (com.avio.player.ui.isTvDevice(this)) {
            com.avio.player.playback.PlaybackLifecycle.silenceAll()
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 26 &&
            com.avio.player.playback.PlaybackLifecycle.playerActive &&
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            runCatching {
                enterPictureInPictureMode(
                    android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()
                )
            }
        }
    }

    /** The system runs short of memory: free image and programme caches first. */
    /** Started again from the TV home screen while running (singleTop). */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        com.avio.player.data.TvHome.handle(intent)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            runCatching { coil3.SingletonImageLoader.get(this).memoryCache?.clear() }
            com.avio.player.data.Catalogs.trimMemory()
        }
    }

    override fun onStop() {
        if (com.avio.player.ui.isTvDevice(this) && !com.avio.player.playback.PlaybackLifecycle.inPip) {
            com.avio.player.playback.PlaybackLifecycle.silenceAll()
        }
        super.onStop()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.avio.player.playback.PlaybackLifecycle.inPip = isInPictureInPictureMode
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.avio.player.data.AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Phones in portrait (players turn to landscape), TV and tablets in landscape.
        requestedOrientation = if (com.avio.player.ui.isPhone(this)) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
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
        com.avio.player.data.ErrorReports.install(this)
        com.avio.player.data.TvHome.handle(intent)
        com.avio.player.data.UiSizeSetting.load(this)
        com.avio.player.data.ThemeSetting.load(this)
        com.avio.player.data.AccentSetting.load(this)
        com.avio.player.ui.FontSetting.load(this)
        // Performance mode first: background, images and player read it.
        com.avio.player.ui.DevicePerf.load(this)
        com.avio.player.ui.GlassPerf.init(this)
        com.avio.player.ui.BackgroundVideoSetting.load(this)
        com.avio.player.data.MediaServers.load(this)
        com.avio.player.data.Profiles.load(this)
        com.avio.player.data.ContentFilter.load(this)
        com.avio.player.data.ContentLayout.load(this)
        com.avio.player.data.ParentalControl.load(this)
        com.avio.player.data.Reminders.load(this)
        com.avio.player.data.Downloads.load(this)
        com.avio.player.ui.ScreenFit.load(this)
        com.avio.player.ui.ImageSetup.install(applicationContext)
        com.avio.player.data.AppLog.init(applicationContext)
        com.avio.player.data.AppLog.i("App", "Start · Version " + com.avio.player.BuildConfig.VERSION_NAME)
        com.avio.player.data.AvioCloud.init(this)
        com.avio.player.data.License.load(this)
        com.avio.player.data.FullVersion.load(this)
        com.avio.player.data.CustomLogos.load(this)
        if (android.os.Build.VERSION.SDK_INT >= 31 && com.avio.player.ui.isTvDevice(this)) {
            runCatching {
                setPictureInPictureParams(
                    android.app.PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()
                )
            }
        }
        setContent {
            // Intro once per app start (not again after rotation), if enabled.
            var showIntro by androidx.compose.runtime.saveable.rememberSaveable {
                // Light mode skips the intro film (one decoder less at start on old boxes).
                mutableStateOf(com.avio.player.data.CatalogSettings.introEnabled(this) &&
                    com.avio.player.ui.DevicePerf.mode != com.avio.player.ui.PerfMode.LITE)
            }
            // Text, tiles and spacing follow the size chosen in the settings.
            val base = androidx.compose.ui.platform.LocalDensity.current
            val factor = com.avio.player.data.UiSizeSetting.current.factor
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(base.density * factor, base.fontScale)
            ) {
                // Licence: check at start and twice a day while the app runs.
                LaunchedEffect(Unit) {
                    while (true) {
                        com.avio.player.data.License.check(this@MainActivity)
                        kotlinx.coroutines.delay(com.avio.player.data.License.CHECK_INTERVAL_MS)
                    }
                }
                // Playlists / media servers sent from the customer portal: at start and every 3 minutes.
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(5_000)
                    // Crash / playback reports from the last run.
                    com.avio.player.data.ErrorReports.flush(this@MainActivity)
                    while (true) {
                        com.avio.player.data.PortalInbox.sync(this@MainActivity)
                        // During the trial a purchase in the portal should show up quickly.
                        if (com.avio.player.data.License.enabled &&
                            com.avio.player.data.License.state != com.avio.player.data.License.State.ACTIVE
                        ) com.avio.player.data.License.check(this@MainActivity)
                        kotlinx.coroutines.delay(3 * 60_000L)
                    }
                }
                com.avio.player.ui.IptvTheme {
                    var profileSetupDone by androidx.compose.runtime.saveable.rememberSaveable {
                        mutableStateOf(com.avio.player.data.Onboarding.isProfileDone(this@MainActivity))
                    }
                    Box(Modifier.fillMaxSize().background(com.avio.player.ui.Az.Bg)) {
                        when {
                            com.avio.player.data.License.locked -> com.avio.player.ui.LicenseLock(onExit = { finish() })
                            com.avio.player.data.FullVersion.locked -> com.avio.player.ui.FullVersionLock(onExit = { finish() })
                            profileSetupDone.not() -> com.avio.player.ui.FirstRunProfileScreen(
                                onFinished = { profileSetupDone = true }
                            )
                            else -> {
                                AzeynApp()
                                com.avio.player.ui.LicenseMessageBanner(Modifier.align(Alignment.TopCenter))
                                com.avio.player.ui.PortalImportBanner(Modifier.align(Alignment.TopCenter))
                            }
                        }
                        // Over the app, so its end can dissolve into the real UI.
                        if (showIntro) com.avio.player.ui.IntroScreen(onFinished = { showIntro = false })
                    }
                }
            }
        }
        // Lists load while the intro plays.
        val app = applicationContext
        com.avio.player.data.Catalogs.scope.launch {
            runCatching { PlaylistRepository(app).all().firstOrNull() }.getOrNull()?.let {
                com.avio.player.data.Catalogs.preload(app, it)
            }
        }
    }
}

@Composable
private fun AzeynApp() {
    var selected by remember { mutableStateOf("Home") }
    // Opened from the Android TV home screen: the home tab plays the entry.
    LaunchedEffect(com.avio.player.data.TvHome.pending) {
        if (com.avio.player.data.TvHome.pending != null) selected = "Home"
    }
    var showAdd by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<PlaylistConfig?>(null) }
    var refreshPlaylists by remember { mutableIntStateOf(0) }
    // New playlist from the customer portal: reload lists.
    LaunchedEffect(com.avio.player.data.PortalInbox.version) {
        if (com.avio.player.data.PortalInbox.version > 0) refreshPlaylists++
    }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var moreExpanded by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    // A screen that takes over the whole display (the players); null = normal app frame.
    var fullscreen by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val liveState = remember { LiveTvState() }
    var preparing by remember { mutableStateOf<PlaylistConfig?>(null) }
    val movieState = remember { VodState() }
    val seriesState = remember { VodState() }
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val repository = remember(context) { PlaylistRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    // Frosted glass for the side bar (blurs the content it opens over).
    val glass = com.avio.player.ui.rememberGlassState()
    com.avio.player.ui.GlassRoot.state = glass
    // Side bar on TV and tablets, bottom bar on phones.
    val wide = !com.avio.player.ui.isPhone(context)

    // Back: sub pages first, then Home, then confirm exit.
    var navFocused by remember { mutableStateOf(false) }
    // First-run after profile: force playlist / Xtream until one source exists.
    var needsPlaylistSetup by remember { mutableStateOf<Boolean?>(null) }
    // "Überspringen": the playlist can also come later from the customer portal.
    val setupPrefs = remember { context.getSharedPreferences("azeyn_settings", android.content.Context.MODE_PRIVATE) }
    var setupSkipped by remember { mutableStateOf(setupPrefs.getBoolean("setup_skipped", false)) }
    LaunchedEffect(refreshPlaylists) {
        needsPlaylistSetup = repository.all().none { it.kind == "XTREAM" || it.kind == "M3U" }
    }
    // Downloads appear in the menu once something was downloaded.
    // Media servers (Jellyfin, Emby, Plex) get their own entry once connected in the settings.
    val serverViews = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val serverStates = remember { HashMap<String, VodState>() }
    var serverOpen by remember { mutableStateOf<ServerOpen?>(null) }
    // Leaving that server's section forgets the title opened from the search.
    LaunchedEffect(selected) { serverOpen?.let { if (selected != it.type.label) serverOpen = null } }
    val serverSections = com.avio.player.data.MediaServerType.entries
        .filter { com.avio.player.data.MediaServers.configs.containsKey(it) }.map { it.label }
    val sections = MainSections.dropLast(1) + serverSections +
        (if (com.avio.player.data.Downloads.items.isNotEmpty()) listOf("Downloads") else emptyList()) +
        MainSections.last()
    val navFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val backToMenu = remember { booleanArrayOf(false) }
    val wideScreen = wide
    androidx.activity.compose.BackHandler(enabled = fullscreen == null) {
        when {
            showAdd -> { showAdd = false; editingPlaylist = null }
            selected == "Playlists" -> selected = "Einstellungen"
            wideScreen && !navFocused -> {
                backToMenu[0] = true
                runCatching { navFocus.requestFocus() }
                backToMenu[0] = false
            }
            !wideScreen && selected != "Home" -> selected = "Home"
            else -> confirmExit = true
        }
    }
    // In-app update: look for a newer version shortly after start.
    var updateInfo by remember { mutableStateOf<com.avio.player.data.UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        if (com.avio.player.data.UpdateChecker.autoCheck(context)) {
            kotlinx.coroutines.delay(2500)
            updateInfo = com.avio.player.data.UpdateChecker.check(context)
        }
    }
    updateInfo?.let { info ->
        if (fullscreen == null) com.avio.player.ui.UpdateDialog(info, onDismiss = { updateInfo = null })
    }
    // The live preview keeps playing while the full-screen player is open and
    // stops only when Live TV is left.
    // Movies, series and media servers start fresh when you come back from another tab
    // (Live TV keeps its place on purpose).
    LaunchedEffect(selected) {
        if (selected != "Filme") movieState.reset()
        if (selected != "Serien") seriesState.reset()
        val server = com.avio.player.data.MediaServerType.ofLabel(selected)
        serverStates.keys.removeAll { server == null || !it.startsWith(server.id + "/") }
        serverViews.keys.removeAll { it != server?.id }
    }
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
            com.avio.player.data.Catalogs.preload(context, it)
        }
    }

    val homeState = remember(refreshPlaylists) { com.avio.player.ui.home.HomeState() }
    val contentEntry = remember { com.avio.player.ui.ContentEntry() }

    // Theme colours already come from IptvTheme; keep composition for sleep/EPG hosts.
    Box {
        // Sleep timer: when it runs out, playback stops and the player closes.
        LaunchedEffect(Unit) {
            while (true) {
                kotlinx.coroutines.delay(10_000)
                if (com.avio.player.playback.SleepTimer.expired()) {
                    com.avio.player.playback.SleepTimer.clear()
                    // Stop playback and close the app completely, so the receiver's own
                    // energy saving (and HDMI-CEC) can put box and TV into standby.
                    fullscreen = null
                    com.avio.player.data.AppLog.i("SleepTimer", "Abgelaufen – App wird geschlossen")
                    android.widget.Toast.makeText(context, tr("Schlaf-Timer: App wird beendet"), android.widget.Toast.LENGTH_LONG).show()
                    kotlinx.coroutines.delay(1500)
                    activity?.finishAndRemoveTask()
                }
            }
        }
        // EPG reminders: shortly before the programme starts, offer to switch.
        var dueReminder by remember { mutableStateOf<com.avio.player.data.Reminder?>(null) }
        LaunchedEffect(Unit) {
            while (true) {
                if (dueReminder == null) com.avio.player.data.Reminders.takeDue()?.let { dueReminder = it }
                kotlinx.coroutines.delay(20_000)
            }
        }
        dueReminder?.let { reminder ->
            AlertDialog(
                onDismissRequest = { dueReminder = null },
                containerColor = Color.Transparent,
                tonalElevation = 0.dp,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                modifier = Modifier.popIn().glassSurface(androidx.compose.foundation.shape.RoundedCornerShape(28.dp), 16.dp),
                title = { com.avio.player.ui.DialogBlur(); Text(tr("Gleich beginnt"), color = com.avio.player.ui.Az.Text) },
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
                    com.avio.player.ui.GlassButton(onClick = {
                        dueReminder = null
                        scope.launch {
                            val playlist = repository.all().firstOrNull { it.id == reminder.playlistId } ?: return@launch
                            val catalog = com.avio.player.data.Catalogs.live(context, playlist)
                            val all = runCatching { catalog.channels(null) }.getOrDefault(emptyList())
                            val channel = all.firstOrNull { it.key == reminder.channelKey } ?: return@launch
                            val groups = runCatching { catalog.groups() }.getOrDefault(emptyList())
                            val list = runCatching { catalog.channels(channel.groupId) }.getOrDefault(emptyList()).ifEmpty { listOf(channel) }
                            com.avio.player.data.PinPrompt.ask(
                                com.avio.player.data.ParentalControl.channelReason(playlist.id, channel.groupId)
                            ) {
                                fullscreen = {
                                    com.avio.player.ui.live.LivePlayerScreen(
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
                containerColor = Color.Transparent,
                tonalElevation = 0.dp,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                modifier = Modifier.popIn().glassSurface(androidx.compose.foundation.shape.RoundedCornerShape(28.dp), 16.dp),
                title = { com.avio.player.ui.DialogBlur(); Text(tr("App beenden?"), color = com.avio.player.ui.Az.Text) },
                text = { Text(tr("Möchtest du rlim Player wirklich verlassen?"), color = Muted) },
                confirmButton = {
                    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    com.avio.player.ui.GlassButton(onClick = { confirmExit = false }, modifier = Modifier.focusRequester(focus),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text(tr("Abbrechen")) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmExit = false; activity?.finish() }) { Text(tr("Beenden"), color = Muted) }
                }
            )
        }
        // Parental PIN question (shown above everything, also over players).
        com.avio.player.ui.PinPromptHost()
        val fullscreenContent = fullscreen
        if (preparing != null) {
            com.avio.player.ui.CatalogPreloadScreen(
                playlist = preparing!!,
                onDone = { preparing = null; selected = "Home" }
            )
        } else if (needsPlaylistSetup == true && !showAdd && !setupSkipped) {
            // First-run playlist gate: reuse the same Login / PhoneSetup form.
            Box(Modifier.fillMaxSize().background(com.avio.player.ui.Az.Bg).padding(com.avio.player.ui.ScreenFit.insets())) {
                AddPlaylistScreen(
                    initial = null,
                    onBack = { },
                    firstRun = true,
                    onSkip = {
                        setupPrefs.edit().putBoolean("setup_skipped", true).apply()
                        setupSkipped = true
                        selected = "Home"
                    },
                    onSave = { config ->
                        scope.launch {
                            runCatching { repository.save(config) }
                                .onSuccess {
                                    refreshPlaylists++
                                    needsPlaylistSetup = false
                                    statusMessage = tr("Playlist wurde lokal gespeichert.")
                                    preparing = config
                                }
                                .onFailure { statusMessage = it.message ?: tr("Playlist konnte nicht gespeichert werden.") }
                        }
                    }
                )
                com.avio.player.ui.DeviceStrip(Modifier.align(Alignment.BottomCenter))
            }
        } else
        androidx.compose.runtime.CompositionLocalProvider(com.avio.player.ui.LocalContentEntry provides contentEntry) {
        // Margin against overscan (Settings → Darstellung → Bildrand).
        BoxWithConstraints(Modifier.fillMaxSize().background(com.avio.player.ui.Az.Bg).padding(com.avio.player.ui.ScreenFit.insets())) {
        val screenW = maxWidth
        val screenH = maxHeight
        Box(Modifier.fillMaxSize().background(com.avio.player.ui.Az.Bg)) {
            val wallpaper = com.avio.player.ui.BackgroundVideoSetting.image
            val bg = com.avio.player.ui.BackgroundVideoSetting
            // Backdrop layer: every glass panel blurs it.
            Box(com.avio.player.ui.BackdropCopy.Source(
                Modifier.fillMaxSize().hazeSource(glass, zIndex = com.avio.player.ui.GlassRoot.BACKDROP),
                image = wallpaper,
                resource = if (wallpaper == null && bg.enabled && liveState.player == null) com.avio.player.R.drawable.bg_azeyn else null,
                dimmed = true
            )) {
            if (wallpaper != null) {
                coil3.compose.AsyncImage(
                    model = java.io.File(wallpaper), contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            } else if (fullscreenContent == null && bg.useAnimated(context) && liveState.player == null) {
                // Full-screen ExoPlayer loop — only on capable devices.
                com.avio.player.ui.BackgroundVideo(Modifier.fillMaxSize())
            } else if (bg.enabled && liveState.player == null) {
                // Low-end: static brand wallpaper instead of the decoder loop.
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(com.avio.player.R.drawable.bg_azeyn),
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            } else com.avio.player.ui.AmbientBackdrop(Modifier.fillMaxSize())
            }
            Column(
                Modifier.fillMaxSize()
                    .focusProperties {
                        // Only while a player covers the app. Otherwise Up still leaves for the nav.
                        if (fullscreenContent != null) {
                            onEnter = { cancelFocusChange() }
                        } else {
                            onExit = {
                                if (requestedFocusDirection != androidx.compose.ui.focus.FocusDirection.Up && !backToMenu[0]) cancelFocusChange()
                            }
                        }
                    }
                    .focusGroup()
            ) {
                if (!wide) {
                    // Phone (portrait): brand and clock on top, sections in the bar at the bottom.
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Brand()
                        Spacer(Modifier.weight(1f))
                        com.avio.player.ui.ClockWeather()
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth()) {
                if (wide) {
                    // TV and tablet: navigation on the left. Narrow it shows icons only and opens
                    // with labels over the content while it has the focus (big tablets: always open).
                    val alwaysOpen = !com.avio.player.ui.isTvDevice(context) && screenW >= 1100.dp
                    val open = alwaysOpen || navFocused
                    val railWidth = if (alwaysOpen) 232.dp else 84.dp
                    Box(Modifier.width(railWidth).fillMaxHeight().zIndex(1f)) {
                    val railShape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)
                    Column(
                        Modifier
                            .wrapContentWidth(Alignment.Start, unbounded = true)
                            .width(if (open) 240.dp else 84.dp)
                            .fillMaxHeight()
                            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
                            // Frosted glass: the content behind blurs when the bar opens over it.
                            .frostedPanel(glass, railShape)
                            .onFocusChanged { navFocused = it.hasFocus }
                            .padding(horizontal = 10.dp, vertical = 14.dp)
                            .onPreviewKeyEvent { event ->
                                if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    androidx.compose.ui.input.key.Key.DirectionLeft -> true
                                    androidx.compose.ui.input.key.Key.DirectionRight ->
                                        contentEntry.focus?.let { it(); true } ?: false
                                    else -> false
                                }
                            }
                    ) {
                        // Clock and date on top, then the brand, then the sections.
                        if (open) Box(Modifier.padding(start = 6.dp, bottom = 6.dp)) { com.avio.player.ui.ClockWeather() }
                        else com.avio.player.ui.RailClock(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
                        Box(Modifier.padding(start = 6.dp).then(if (open) Modifier else Modifier.align(Alignment.CenterHorizontally))) { Brand(compact = !open) }
                        Spacer(Modifier.height(14.dp))
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            sections.forEach { item ->
                                val active = selected == item && !showAdd
                                com.avio.player.ui.AzNavTab(
                                    icon = navIcon(item),
                                    label = item,
                                    active = active,
                                    showLabel = open,
                                    pill = true,
                                    onClick = { selected = item; showAdd = false; statusMessage = null },
                                    modifier = Modifier.fillMaxWidth().then(if (active) Modifier.focusRequester(navFocus) else Modifier)
                                )
                            }
                        }
                    }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().hazeSource(glass, zIndex = com.avio.player.ui.GlassRoot.CONTENT)) {
                Box(Modifier.weight(1f).fillMaxWidth().enterOnChange(if (showAdd) "+add" else selected, dx = 28.dp, dy = 0.dp)) {
                when {
                    showAdd -> AddPlaylistScreen(
                        initial = editingPlaylist,
                        onBack = { showAdd = false; editingPlaylist = null },
                        onSave = { config ->
                            scope.launch {
                                runCatching { repository.save(config) }
                                    .onFailure { com.avio.player.data.AppLog.e("Playlist", "Speichern fehlgeschlagen", it) }
                                    .onSuccess {
                                        com.avio.player.data.AppLog.i("Playlist", "Gespeichert: Typ ${config.kind}")
                                        refreshPlaylists++
                                        needsPlaylistSetup = false
                                        statusMessage = tr("Playlist wurde lokal gespeichert.")
                                        showAdd = false
                                        editingPlaylist = null
                                        preparing = config
                                    }
                                    .onFailure { statusMessage = it.message ?: tr("Playlist konnte nicht gespeichert werden.") }
                            }
                        }
                    )
                    selected == "Home" -> key(refreshPlaylists, com.avio.player.data.ContentFilter.version, com.avio.player.data.Profiles.current.id) {
                        com.avio.player.ui.home.HomeScreen(
                            repository = repository,
                            onAddPlaylist = { editingPlaylist = null; showAdd = true },
                            onOpenMovie = { val from = selected; movieState.detail = it; movieState.backTo = { selected = from }; selected = "Filme" },
                            onOpenSeries = { val from = selected; seriesState.detail = it; seriesState.backTo = { selected = from }; selected = "Serien" },
                            onShowAllMovies = { movieState.groupId = null; movieState.detail = null; selected = "Filme" },
                            onShowAllSeries = { seriesState.groupId = null; seriesState.detail = null; selected = "Serien" },
                            openFullscreen = { fullscreen = it },
                            onOpenLive = { playlistId, channel ->
                                liveState.playlistId = playlistId
                                if (playlistId !in liveState.expanded) liveState.expanded.add(playlistId)
                                liveState.pendingPlay = playlistId to channel
                                selected = "Live TV"
                            },
                            state = homeState
                        )
                    }
                    selected == "Favoriten" -> FavoritesScreen(repository = FavoritesRepository(context.applicationContext))
                    selected == "Verlauf" -> PlaybackHistoryScreen()
                    selected == "Einstellungen" -> com.avio.player.ui.settings.AppSettingsScreen(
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
                        playlistsVersion = refreshPlaylists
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
                    selected == "Suche" -> com.avio.player.ui.search.SearchScreen(
                        repository = repository,
                        onOpenMovie = { val from = selected; movieState.detail = it; movieState.backTo = { selected = from }; selected = "Filme" },
                        onOpenSeries = { val from = selected; seriesState.detail = it; seriesState.backTo = { selected = from }; selected = "Serien" },
                        onOpenServer = { type, kind, item ->
                            val from = selected
                            serverOpen = ServerOpen(type, kind, item) { selected = from }
                            selected = type.label
                        },
                        openFullscreen = { fullscreen = it }
                    )
                    selected == "Downloads" -> com.avio.player.ui.DownloadsScreen { fullscreen = it }
                    selected == "Live TV" -> key(refreshPlaylists, com.avio.player.data.ContentFilter.version, com.avio.player.data.Profiles.current.id) { LiveTvScreen(repository, liveState) { fullscreen = it } }
                    selected == "Filme" -> key(refreshPlaylists, com.avio.player.data.ContentFilter.version, com.avio.player.data.Profiles.current.id) { VodScreen(repository, VodKind.MOVIES, movieState) { fullscreen = it } }
                    selected == "Serien" -> key(refreshPlaylists, com.avio.player.data.ContentFilter.version, com.avio.player.data.Profiles.current.id) { VodScreen(repository, VodKind.SERIES, seriesState) { fullscreen = it } }
                    com.avio.player.data.MediaServerType.ofLabel(selected) != null -> {
                        val type = com.avio.player.data.MediaServerType.ofLabel(selected)!!
                        com.avio.player.data.MediaServers.config(type)?.let { server ->
                            key(type) {
                                val open = serverOpen?.takeIf { it.type == type }
                                if (open != null) key(open) {
                                    // A title from the search: its detail page straight away, Back returns to the search.
                                    val st = remember(open) { VodState().apply { detail = open.item; backTo = { serverOpen = null; open.back() } } }
                                    VodScreen(repository, open.kind, st, fixedSource = server.copy(id = type.id + "/")) { fullscreen = it }
                                } else MediaServerScreen(repository, type, server, serverViews[type.id], { serverViews[type.id] = it }, serverStates) { fullscreen = it }
                            }
                        } ?: PlaceholderScreen(selected)
                    }
                    else -> PlaceholderScreen(selected)
                }
                }
                statusMessage?.let { Text(it, color=Cyan, modifier=Modifier.padding(horizontal=20.dp, vertical=8.dp)) }
                com.avio.player.ui.DeviceStrip()
                }
                }
                if (!wide && !showAdd) {
                    NavigationBar(
                        modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
                            .frostedPanel(glass, androidx.compose.foundation.shape.RoundedCornerShape(26.dp)),
                        containerColor = Color.Transparent,
                        tonalElevation = 0.dp
                    ) {
                        sections.forEach { item ->
                            NavigationBarItem(
                                selected = selected == item,
                                onClick = { selected = item },
                                icon = {
                                    androidx.compose.material3.Icon(
                                        navIcon(item),
                                        contentDescription = tr(item),
                                        tint = if (selected == item) Cyan else Muted
                                    )
                                },
                                label = { Text(tr(item), fontSize = 10.sp, maxLines = 1) },
                                colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                                    indicatorColor = com.avio.player.ui.Az.Secondary,
                                    selectedTextColor = com.avio.player.ui.Az.Text,
                                    unselectedTextColor = com.avio.player.ui.Az.Muted
                                ),
                                alwaysShowLabel = true
                            )
                        }
                    }
                }
            }
            val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            // Registered before the player, so this runs first and the player's own
            // requestFocus (play button) lands afterwards.
            LaunchedEffect(fullscreenContent != null) {
                if (fullscreenContent != null) focusManager.clearFocus(force = true)
                // Phone: video in landscape, the app itself in portrait.
                if (activity != null && com.avio.player.ui.isPhone(activity)) {
                    activity.requestedOrientation = if (fullscreenContent != null)
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                }
            }
            fullscreenContent?.let { player ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .zIndex(2f)
                        .background(Color.Black)
                        .focusProperties { onExit = { cancelFocusChange() } }
                        .focusGroup()
                ) { player() }
            }
        }
        }
        }
    }
}

private val MainSections = listOf("Home", "Live TV", "Filme", "Serien", "Einstellungen")

@Composable private fun Brand(compact: Boolean = false) {
    Row(Modifier.padding(start = 2.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        com.avio.player.ui.IptvBrand(compact = compact)
    }
}

private fun navIcon(section: String) = when (section) {
    "Live TV" -> com.avio.player.ui.AzIcons.LiveTv
    "Filme" -> com.avio.player.ui.AzIcons.Movie
    "Serien" -> com.avio.player.ui.AzIcons.Series
    "Favoriten" -> com.avio.player.ui.AzIcons.Favorite
    "Suche" -> com.avio.player.ui.AzIcons.Search
    "Einstellungen" -> com.avio.player.ui.AzIcons.Settings
    "Downloads" -> com.avio.player.ui.AzIcons.Download
    "Jellyfin", "Emby", "Plex" -> com.avio.player.ui.AzIcons.Playlist
    else -> com.avio.player.ui.AzIcons.Home
}
@Composable private fun AddPlaylistScreen(
    initial: PlaylistConfig? = null,
    onBack: () -> Unit,
    onSave: (PlaylistConfig) -> Unit,
    firstRun: Boolean = false,
    onSkip: (() -> Unit)? = null
) {
    var type by remember(initial?.id){mutableStateOf(when (initial?.kind) { "M3U" -> "M3U URL"; else -> "Xtream Codes" })}
    var name by remember(initial?.id){mutableStateOf(initial?.name.orEmpty())}; var server by remember(initial?.id){mutableStateOf(initial?.endpoint.orEmpty())}
    var user by remember(initial?.id){mutableStateOf(initial?.username.orEmpty())}; var password by remember(initial?.id){mutableStateOf(initial?.secret.orEmpty())}; var m3u by remember(initial?.id){mutableStateOf(initial?.endpoint.orEmpty())}; var epgUrl by remember(initial?.id){mutableStateOf(initial?.epgUrl.orEmpty())}
    var error by remember{mutableStateOf<String?>(null)}
    var showPassword by remember(initial?.id){mutableStateOf(false)}
    var testing by remember { mutableStateOf(false) }
    var connectionUi by remember { mutableStateOf<com.avio.player.ui.ConnectionUiState?>(null) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 820.dp)
        .glass(RoundedCornerShape(com.avio.player.ui.AzRadii.dialog)).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(if (firstRun) tr("EINRICHTUNG") else if (initial == null) tr("ANMELDEN") else tr("KONTO BEARBEITEN"), color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
        Text(
            if (firstRun) tr("Playlist oder Xtream Codes verbinden")
            else if (initial == null) tr("Server verbinden")
            else tr("Zugangsdaten aktualisieren"),
            color = com.avio.player.ui.Az.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold
        )
        if (firstRun) {
            Text(tr("Als Nächstes brauchst du deine Playlist-URL oder Xtream-Zugangsdaten. Du kannst sie auch per Handy eingeben."), color = Muted, fontSize = 14.sp)
            if (onSkip != null) {
                var licenseOpen by remember { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.avio.player.ui.TvPill("🔑 Lizenz & Portal", selected = licenseOpen) { licenseOpen = !licenseOpen }
                    com.avio.player.ui.TvPill("Überspringen ›") { onSkip() }
                }
                Text(tr("Playlist auch später im Kundenportal eintragen – mit Geräte-ID und Device Key (unten am Bildschirm)."), color = Muted, fontSize = 13.sp)
                if (licenseOpen) com.avio.player.ui.LicenseCard()
            }
        }
        var phoneOpen by remember { mutableStateOf(false) }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            listOf("Xtream Codes","M3U URL").forEach { option ->
                com.avio.player.ui.TvPill(option, selected = type == option) { type = option; error = null; connectionUi = null }
            }
            Spacer(Modifier.width(12.dp))
            com.avio.player.ui.TvPill("📱 Per Handy eingeben") { phoneOpen = true }
        }
        if (phoneOpen) {
            com.avio.player.ui.PhoneSetupPanel(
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
        LaunchedEffect(Unit) { com.avio.player.ui.focusSoon(firstField) }
        com.avio.player.ui.TvTextField(name, { name = it }, "Playlist-Name (optional)", Modifier.focusRequester(firstField),
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
        if(type!="M3U URL") {
            com.avio.player.ui.TvTextField(server, { server = it }, "Server-URL (http://…)")
            com.avio.player.ui.TvTextField(user, { user = it }, "Benutzername", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.avio.player.ui.TvTextField(password, { password = it }, "Passwort", Modifier.weight(1f), password = !showPassword,
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
                Spacer(Modifier.width(10.dp))
                com.avio.player.ui.TvPill(if (showPassword) "Verbergen" else "Anzeigen") { showPassword = !showPassword }
            }
        } else com.avio.player.ui.TvTextField(m3u, { m3u = it }, "M3U-Playlist-URL")
        com.avio.player.ui.TvTextField(epgUrl, { epgUrl = it }, "EPG-URL (optional, XMLTV)")
        Text(tr("Zugangsdaten und EPG-Adresse werden lokal geschützt gespeichert. Es werden keine Sender bereitgestellt."),color=Muted,fontSize=12.sp)
        fun runConnectionTest() {
            val endpoint=if(type!="M3U URL") server.trim().trimEnd('/') else m3u.trim()
            if (endpoint.isBlank() || (!endpoint.startsWith("https://",true) && !endpoint.startsWith("http://",true))) {
                error = tr("Bitte eine gültige Server- oder M3U-URL eingeben.")
                connectionUi = com.avio.player.ui.ConnectionUiState.ERROR
                return
            }
            if (type=="Xtream Codes" && (user.isBlank() || password.isBlank())) {
                error = tr("Benutzername und Passwort fehlen.")
                connectionUi = com.avio.player.ui.ConnectionUiState.ERROR
                return
            }
            testing = true; error = null
            connectionUi = com.avio.player.ui.ConnectionUiState.CONNECTING
            scope.launch {
                val result = runCatching {
                    when (type) {
                        "M3U URL" -> M3uDownloadClient().download(endpoint).isNotEmpty()
                        else -> {
                            val cfg = PlaylistConfig(
                                id = "test", name = "test", kind = "XTREAM",
                                endpoint = endpoint, username = user.trim(), secret = password
                            )
                            XtreamApi().liveCategories(cfg).isNotEmpty() || XtreamApi().vodCategories(cfg).isNotEmpty()
                        }
                    }
                }
                testing = false
                connectionUi = result.fold(
                    onSuccess = { hasContent ->
                        if (hasContent) com.avio.player.ui.ConnectionUiState.SUCCESS
                        else com.avio.player.ui.ConnectionUiState.EMPTY
                    },
                    onFailure = {
                        error = it.message ?: tr("Server nicht erreichbar oder Zugangsdaten ungültig.")
                        com.avio.player.ui.ConnectionUiState.ERROR
                    }
                )
            }
        }
        connectionUi?.let { st ->
            com.avio.player.ui.AzConnectionStatePanel(
                state = st,
                onRetry = if (st == com.avio.player.ui.ConnectionUiState.ERROR || st == com.avio.player.ui.ConnectionUiState.EMPTY) {
                    { runConnectionTest() }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (connectionUi == null || connectionUi == com.avio.player.ui.ConnectionUiState.ERROR) {
            error?.takeIf { connectionUi != com.avio.player.ui.ConnectionUiState.ERROR }?.let {
                com.avio.player.ui.AzErrorBanner(it)
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
            if (!firstRun) com.avio.player.ui.AzSecondaryButton("Zurück", onBack)
            com.avio.player.ui.AzSecondaryButton("Testen", { runConnectionTest() }, enabled = !testing)
            com.avio.player.ui.AzPrimaryButton("Speichern", {
                val endpoint=if(type!="M3U URL") server.trim().trimEnd('/') else m3u.trim()
                when {
                    endpoint.isBlank() -> error=tr("Bitte eine Server- oder M3U-URL eingeben.")
                    !endpoint.startsWith("https://",true) && !endpoint.startsWith("http://",true) -> error=tr("Die URL muss mit http:// oder https:// beginnen.")
                    type=="Xtream Codes" && (user.isBlank() || password.isBlank()) -> error=tr("Benutzername und Passwort fehlen.")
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
            }, enabled = !testing)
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
            Text(tr("Playlists"),color=com.avio.player.ui.Az.Text,fontSize=28.sp,fontWeight=FontWeight.Bold)
            com.avio.player.ui.GlassButton(onClick=onAdd,colors=ButtonDefaults.buttonColors(containerColor=Violet)){Text(tr("Hinzufügen"))}
        }
        error?.let { Text(it,color=Color(0xFFFF7777)) }
        if(playlists.isEmpty()) Text(tr("Noch keine Playlists gespeichert."),color=Muted)
        LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            items(playlists,key={it.id}) { item ->
                var focused by remember { mutableStateOf(false) }; Row(Modifier.fillMaxWidth().background(if(focused) com.avio.player.ui.Az.FocusFill else Color.Transparent, RoundedCornerShape(12.dp)).border(1.dp, if(focused) com.avio.player.ui.Az.FocusEdge else com.avio.player.ui.Az.Outline, RoundedCornerShape(12.dp)).onFocusChanged{focused=it.isFocused}.focusable().padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name,color=com.avio.player.ui.Az.Text,fontWeight=FontWeight.Bold)
                        Text(when(item.kind){"XTREAM"->tr("Xtream Codes");else->tr("M3U-URL")},color=Muted,fontSize=12.sp)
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
    var seasons by remember { mutableStateOf<List<com.avio.player.data.XtreamSeason>>(emptyList()) }
    var seriesLoading by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf<List<com.avio.player.data.XtreamCategory>>(emptyList()) }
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
    val contentCache = remember(context) { com.avio.player.data.ContentCacheRepository(context.applicationContext) }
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
                        item.categoryId?.let { com.avio.player.data.XtreamCategory(it, item.title) }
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
                    contentCache.save(source.id, section, null, m3uEntries.map { com.avio.player.data.CachedContent(it.title, it.streamUrl, it.logoUrl, it.group, it.tvgId) })
                } else {
                    if (section == "Live TV") {
                        categories = xtream.liveCategories(source)
                        contentCache.save(source.id, "Live TV-groups", null, categories.map { com.avio.player.data.CachedContent(it.name, "", null, null, null, categoryId = it.id) })
                        xtreamEntries = xtream.liveStreams(source, categoryId)
                    } else {
                        categories = emptyList()
                        xtreamEntries = when (section) {
                            "Filme" -> xtream.vodStreams(source)
                            else -> xtream.series(source)
                        }
                    }
                    contentCache.save(source.id, section, if (section == "Live TV") categoryId else null, xtreamEntries.map {
                        com.avio.player.data.CachedContent(it.name, "", it.streamIcon, null, null, it.id, it.categoryId, it.streamType, it.containerExtension, it.epgChannelId)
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
                Text(selectedSeries!!.name, color = com.avio.player.ui.Az.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            if (seriesLoading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Cyan)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(seasons, key = { it.seasonNumber }) { season ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(season.name, color = Cyan, fontWeight = FontWeight.Bold)
                        season.episodes.forEach { episode ->
                            val episodeUrl = runCatching { XtreamPlaybackUrlBuilder.build(chosen!!, XtreamMediaType.SERIES_EPISODE, episode.id, episode.containerExtension) }.getOrNull()
                            val episodeKey = chosen?.let { FavoritesRepository.key(it.id, "episode:" + episode.id) }
                            Row(Modifier.fillMaxWidth().glassOutline(RoundedCornerShape(12.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(episode.episodeNumber?.let { "E$it · " }.orEmpty() + episode.title, color = com.avio.player.ui.Az.Text, modifier = Modifier.weight(1f).clickable {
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
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                        containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                        modifier = Modifier.glassSurface(androidx.compose.foundation.shape.RoundedCornerShape(18.dp), 12.dp)) {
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
                    DropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false },
                        containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                        modifier = Modifier.glassSurface(androidx.compose.foundation.shape.RoundedCornerShape(18.dp), 12.dp)) {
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
                            Row(Modifier.fillMaxWidth().glassOutline(RoundedCornerShape(12.dp)).clickable { playing = PlaybackItem(entry.title, entry.streamUrl, entry.group, playlistId = chosen?.id) }.focusable().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.title, color = com.avio.player.ui.Az.Text, fontWeight = FontWeight.SemiBold)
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
                            Row(Modifier.fillMaxWidth().glassOutline(RoundedCornerShape(12.dp)).clickable {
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
                                    Text(entry.name, color = com.avio.player.ui.Az.Text, fontWeight = FontWeight.SemiBold)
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
    val history = remember(context) { com.avio.player.data.PlaybackHistoryRepository(context.applicationContext) }
    val cache = remember(context) { com.avio.player.data.ContentCacheRepository(context.applicationContext) }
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
            Column(Modifier.fillMaxWidth().glassOutline(RoundedCornerShape(12.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message, color = Color(0xFFFF8585))
                com.avio.player.ui.GlassButton(onClick = { playback.retry(item) }, colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text(tr("Erneut versuchen")) }
            }
        }
    }
}

private fun favoriteKind(item: FavoriteItem): String {
    val sub = item.subtitle.orEmpty()
    val key = item.key.lowercase()
    return when {
        sub.equals("Live TV", ignoreCase = true) || key.startsWith("live:") -> "Live"
        sub.contains("Serie", ignoreCase = true) || key.contains("series") || key.contains("serie") -> "Serien"
        sub.equals("Filme", ignoreCase = true) || key.contains("movie") || key.contains("vod") -> "Filme"
        else -> "Filme"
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
    var filter by remember { mutableStateOf("Alle") }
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
    val filtered = remember(favorites, filter) {
        if (filter == "Alle") favorites else favorites.filter { favoriteKind(it) == filter }
    }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("MERKLISTE"), color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
        Text(tr("Favoriten"), color = com.avio.player.ui.Az.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        com.avio.player.ui.AzTabRow(
            tabs = listOf("Alle", "Live", "Filme", "Serien"),
            selected = filter,
            onSelect = { filter = it }
        )
        loadError?.let { com.avio.player.ui.AzErrorBanner(it) }
        if (filtered.isEmpty() && loadError == null) {
            com.avio.player.ui.AzInfoCard(
                "Keine Favoriten",
                if (filter == "Alle") "Noch keine Favoriten gespeichert." else "Keine Favoriten in dieser Kategorie."
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(filtered, key = { i, x -> "${x.key}#$i" }) { _, item ->
                var focused by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(com.avio.player.ui.AzRadii.card))
                        .background(SurfaceAz)
                        .neonFocus(focused)
                        .onFocusChanged { focused = it.isFocused }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).clickable { playing = PlaybackItem(item.title, item.streamUrl, item.subtitle, playlistId = item.playlistId) }.focusable()) {
                        Text(item.title, color = com.avio.player.ui.Az.Text, fontWeight = FontWeight.SemiBold)
                        Text((item.subtitle ?: tr("Gespeicherter Stream")) + " · " + favoriteKind(item), color = Muted, fontSize = 12.sp)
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
        Text(tr("rlim GUIDE"), color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
        Text(tr("Programmübersicht"), color = com.avio.player.ui.Az.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        if (playlists.isEmpty()) Text(tr("Bitte zuerst eine Playlist hinzufügen."), color = Muted) else {
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth().focusable()) { Text(chosen?.name ?: tr("Quelle wählen")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                        containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                        modifier = Modifier.glassSurface(androidx.compose.foundation.shape.RoundedCornerShape(18.dp), 12.dp)) {
                    playlists.forEach { item -> DropdownMenuItem(text = { Text(item.name) }, onClick = { selectedId = item.id; guide = null; m3uEntries = emptyList(); xtreamEntries = emptyList(); dayOffset = 0; error = null; menu = false }) }
                }
            }
            com.avio.player.ui.GlassButton(enabled = chosen?.epgUrl != null && !loading, onClick = {
                val source = chosen ?: return@GlassButton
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
                    Text(if (dayOffset == 0) tr("Heute") else if (dayOffset == 1) tr("Morgen") else java.text.SimpleDateFormat("EEE, dd.MM.", java.util.Locale.getDefault()).format(calendar.time), color = com.avio.player.ui.Az.Text)
                    OutlinedButton(onClick = { dayOffset = (dayOffset + 1).coerceAtMost(6) }) { Text("›") }
                }
                Text("${programmes.size} Sendungen · XMLTV", color = Muted, fontSize = 12.sp)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(programmes) { programme ->
                        val m3u = m3uEntries.firstOrNull { it.tvgId == programme.channelId }
                        val xt = xtreamEntries.firstOrNull { it.epgChannelId == programme.channelId }
                        val isNow = programme.startTime.time <= now && programme.endTime.time > now
                        var focused by remember { mutableStateOf(false) }; Column(Modifier.fillMaxWidth().background(if(focused) com.avio.player.ui.Az.FocusFill else Color.Transparent, RoundedCornerShape(12.dp)).border(1.dp, if(focused) com.avio.player.ui.Az.FocusEdge else com.avio.player.ui.Az.Outline, RoundedCornerShape(12.dp)).onFocusChanged{focused=it.isFocused}.focusable().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(m3u?.title ?: xt?.name ?: names[programme.channelId] ?: programme.channelId, color = Cyan, fontWeight = FontWeight.Bold)
                            Text(programme.title, color = com.avio.player.ui.Az.Text, fontWeight = FontWeight.SemiBold)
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
    var seasons by remember { mutableStateOf<List<com.avio.player.data.XtreamSeason>>(emptyList()) }
    var seriesLoading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val playback = remember(context) { MediaPlayback(context.applicationContext) }
    DisposableEffect(playback) { onDispose { playback.release() } }
    val scope = rememberCoroutineScope(); val m3u = remember { M3uDownloadClient() }; val xtream = remember { XtreamApi() }
    LaunchedEffect(Unit) { runCatching { repository.all() }.onSuccess { playlists = it }.onFailure { error = it.message ?: tr("Playlists konnten nicht geladen werden.") } }
    val filtered = results.filter { it.item.title.contains(query.trim(), ignoreCase = true) || it.item.subtitle.orEmpty().contains(query.trim(), ignoreCase = true) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("SUCHEN"), color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
        Text(tr("Inhalte finden"), color = com.avio.player.ui.Az.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().focusable(), singleLine = true, label = { Text(tr("Sender, Film oder Serie suchen")) })
        com.avio.player.ui.GlassButton(enabled = !loading && playlists.isNotEmpty(), onClick = { scope.launch {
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
            var focused by remember { mutableStateOf(false) }; Row(Modifier.fillMaxWidth().background(if(focused) com.avio.player.ui.Az.FocusFill else Color.Transparent, RoundedCornerShape(12.dp)).border(1.dp, if(focused) com.avio.player.ui.Az.FocusEdge else com.avio.player.ui.Az.Outline, RoundedCornerShape(12.dp)).onFocusChanged{focused=it.isFocused}.clickable(enabled = result.item.url.isNotBlank() || result.seriesId != null) {
                if (result.seriesId != null) {
                    selectedSeries = result; seasons = emptyList(); seriesLoading = true
                    scope.launch { runCatching { xtream.seriesDetails(result.playlist!!, result.seriesId) }.onSuccess { seasons = it }.onFailure { error = it.message ?: tr("Seriendetails konnten nicht geladen werden.") }; seriesLoading = false }
                } else playing = result.item
            }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(result.item.title, color = com.avio.player.ui.Az.Text, fontWeight = FontWeight.SemiBold); Text(result.item.subtitle.orEmpty(), color = Muted, fontSize = 12.sp) }
                Text(if (result.seriesId == null) tr("Abspielen") else tr("Staffeln"), color = Cyan)
            }
        } }
        selectedSeries?.let { series ->
            TextButton(onClick = { selectedSeries = null; seasons = emptyList() }) { Text(tr("‹ Zurück zur Suche")) }
            Text(series.item.title, color = com.avio.player.ui.Az.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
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
    val repository = remember(context) { com.avio.player.data.PlaybackHistoryRepository(context.applicationContext) }
    val playback = remember(context) { MediaPlayback(context.applicationContext) }
    DisposableEffect(playback) { onDispose { playback.release() } }
    var entries by remember { mutableStateOf<List<com.avio.player.data.PlaybackHistoryItem>>(emptyList()) }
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
            Column { Text(tr("DEINE AKTIVITÄTEN"), color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp); Text(tr("Wiedergabeverlauf"), color = com.avio.player.ui.Az.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
            TextButton(onClick = { scope.launch { repository.clear(); refresh() } }, enabled = entries.isNotEmpty()) { Text(tr("Leeren"), color = Color(0xFFFF8585)) }
        }
        loadError?.let { Text(it, color = Color(0xFFFF8585)) }
        if (entries.isEmpty() && loadError == null) Text(tr("Hier erscheinen deine zuletzt gestarteten Streams."), color = Muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) { items(entries) { entry ->
            Row(Modifier.fillMaxWidth().glassOutline(RoundedCornerShape(12.dp)).clickable { playing = PlaybackItem(entry.title, entry.url, entry.subtitle, entry.positionMs, entry.playlistId) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(entry.title, color = com.avio.player.ui.Az.Text, fontWeight = FontWeight.SemiBold); Text(if (entry.positionMs > 0L) tr("Fortsetzen · ") + (entry.positionMs / 60000L) + tr(" Min. gesehen") else entry.subtitle ?: tr("Zuletzt gestartet"), color = Muted, fontSize = 12.sp) }
                Text(tr("Abspielen"), color = Cyan)
            }
        } }
    }
}
@Composable private fun SettingsScreen() {
    val context = LocalContext.current
    val history = remember(context) { com.avio.player.data.PlaybackHistoryRepository(context.applicationContext) }
    val cache = remember(context) { com.avio.player.data.ContentCacheRepository(context.applicationContext) }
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
        Text(tr("App-Informationen"),color=com.avio.player.ui.Az.Text,fontSize=22.sp,fontWeight=FontWeight.Bold)
        Column(Modifier.fillMaxWidth().glassOutline(RoundedCornerShape(12.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(tr("rlim Player"),color=com.avio.player.ui.Az.Text,fontWeight=FontWeight.SemiBold);Text("v$version",color=Muted)}
            Text(tr("Android TV · Google TV · Android"),color=Muted,fontSize=13.sp)
            Text(tr("Inhalte und Playlists werden vom Nutzer bereitgestellt."),color=Muted,fontSize=13.sp)
        }
        dataError?.let { Text(it, color = Color(0xFFFF8585)) }
        Text(tr("DATENVERWALTUNG"),color=Muted,fontSize=11.sp,letterSpacing=2.sp)
        Column(Modifier.fillMaxWidth().glassOutline(RoundedCornerShape(12.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(tr("Wiedergabeverlauf"),color=com.avio.player.ui.Az.Text,fontWeight=FontWeight.SemiBold)
            Text("$historyCount gespeicherte Einträge. Wiedergabeadressen werden lokal verschlüsselt gespeichert.",color=Muted,fontSize=13.sp)
            com.avio.player.ui.GlassButton(onClick={scope.launch { runCatching { history.clear(); historyCount=0; message=tr("Wiedergabeverlauf gelöscht.") }.onFailure { message=it.message ?: tr("Löschen fehlgeschlagen.") } }},enabled=historyCount>0,colors=ButtonDefaults.buttonColors(containerColor=Violet)){Text(tr("Verlauf löschen"))}
        }
        Column(Modifier.fillMaxWidth().glassOutline(RoundedCornerShape(12.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(tr("Inhaltscache"),color=com.avio.player.ui.Az.Text,fontWeight=FontWeight.SemiBold)
            Text("$cacheCount gespeicherte Kataloge · ca. ${cacheBytes / 1024L} KB",color=Muted,fontSize=13.sp)
            Text(tr("Der Cache beschleunigt den Einstieg. Nach 24 Stunden werden alte Kataloge automatisch entfernt. Beim Aktualisieren werden die Inhalte erneut vom Playlist-Anbieter geladen."),color=Muted,fontSize=12.sp)
            com.avio.player.ui.GlassButton(onClick={scope.launch { runCatching { cache.clearAll(); cacheCount=0; cacheBytes=0L; message=tr("Inhaltscache gelöscht.") }.onFailure { message=it.message ?: tr("Cache konnte nicht gelöscht werden.") } }},enabled=cacheCount>0,colors=ButtonDefaults.buttonColors(containerColor=Violet)){Text(tr("Inhaltscache löschen"))}
        }
        Text(tr("DATENSCHUTZ"),color=Muted,fontSize=11.sp,letterSpacing=2.sp)
        Text(tr("rlim stellt keine TV-Sender, Filme oder Serien bereit. Verbindungsdaten deiner eigenen Playlists werden lokal auf diesem Gerät gespeichert."),color=Muted,fontSize=13.sp)
        message?.let { Text(it,color=Cyan) }
    }
}
@Composable private fun PlaceholderScreen(title:String) {
    Box(Modifier.fillMaxSize().padding(24.dp),contentAlignment=Alignment.Center) {
        Column(horizontalAlignment=Alignment.CenterHorizontally){Text(tr(title),color=com.avio.player.ui.Az.Text,fontSize=30.sp,fontWeight=FontWeight.Bold);Text(tr("Dieser Bereich wird als nächstes angebunden."),color=Muted)}
    }
}

/**
 * A media server (Jellyfin, Emby or Plex) in its own menu entry: the server's
 * libraries as tabs, each shown like the movie/series pages.
 */
@Composable
private fun MediaServerScreen(
    repository: PlaylistRepository,
    type: com.avio.player.data.MediaServerType,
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
            if (type == com.avio.player.data.MediaServerType.PLEX)
                com.avio.player.data.PlexClient(server, com.avio.player.data.MediaServers.plexClientId(context)).views()
            else com.avio.player.data.JellyfinClient(server).views()
        }
            .onSuccess { views = it }
            .onFailure {
                com.avio.player.data.AppLog.e(type.label, "Bibliotheken nicht lesbar", it)
                error = it.message ?: "${type.label} ist nicht erreichbar."
            }
    }
    val list = views
    when {
        error != null -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(error!!, color = com.avio.player.ui.Az.Error, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                com.avio.player.ui.TvPill("Erneut versuchen", selected = true) { attempt++ }
            }
        }
        list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { com.avio.player.ui.ExpressiveLoading(color = Cyan) }
        list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(tr("Auf dem Server gibt es keine Film- oder Serienbibliothek."), color = Muted)
        }
        else -> {
            // "Start" first: continue watching and next episodes; then the libraries.
            val tabs = listOf(Triple(SERVER_HOME, tr("Start"), "home")) + list
            val current = tabs.firstOrNull { it.first == viewId } ?: tabs.first()
            Column(Modifier.fillMaxSize()) {
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(tabs.size) { i ->
                        val view = tabs[i]
                        com.avio.player.ui.TvPill(view.second, selected = view.first == current.first) { onView(view.first) }
                    }
                }
                Box(Modifier.weight(1f)) {
                    if (current.first == SERVER_HOME) {
                        com.avio.player.ui.vod.ServerHomeScreen(type, server, openFullscreen)
                    } else key(current.first) {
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

/** A media-server title picked in the search, shown in that server's section. */
private class ServerOpen(val type: com.avio.player.data.MediaServerType, val kind: VodKind, val item: com.avio.player.data.VodItem, val back: () -> Unit)

/** Tab id of a media server's start page (not a library id). */
private const val SERVER_HOME = "__home__"
