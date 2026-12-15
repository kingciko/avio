package com.avio.player.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Player

/**
 * Playback and the app's visibility: when AVIO goes to the background (Home
 * on the TV, or the phone's mini player is closed) playback stops; on phones
 * a running player continues in a small picture-in-picture window.
 */
object PlaybackLifecycle {
    /** A full-screen player is open (Home on a phone then switches to the mini player). */
    var playerActive by mutableStateOf(false)
    /** The app is shown as the small picture-in-picture window. */
    var inPip by mutableStateOf(false)

    private val players = java.util.Collections.newSetFromMap(java.util.WeakHashMap<Player, Boolean>())

    fun watch(player: Player) { players.add(player) }
    fun unwatch(player: Player) { players.remove(player) }

    /** Stops every player still held by the UI. Used when a TV leaves the app. */
    fun silenceAll() {
        players.toList().forEach { player ->
            runCatching {
                player.playWhenReady = false
                player.stop()
            }
        }
    }
}

/**
 * Stops [player] when the app is no longer visible. Live TV is stopped (and
 * restarted when the app comes back), movies are paused at their position.
 */
@Composable
fun StopInBackground(player: Player, live: Boolean, foreground: Boolean = true) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val television = androidx.compose.runtime.remember(context) { com.avio.player.ui.isTvDevice(context) }
    DisposableEffect(owner, player, television, foreground) {
        if (foreground) PlaybackLifecycle.playerActive = true
        PlaybackLifecycle.watch(player)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // PiP keeps the activity started, so this does not run while the phone mini player is up.
                Lifecycle.Event.ON_STOP -> if (!PlaybackLifecycle.inPip) {
                    player.playWhenReady = false
                    if (live || television) player.stop() else player.pause()
                }
                Lifecycle.Event.ON_START -> if (!television && live && !PlaybackLifecycle.inPip &&
                    player.playbackState == Player.STATE_IDLE && player.currentMediaItem != null
                ) {
                    player.prepare()
                    player.playWhenReady = true
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            PlaybackLifecycle.unwatch(player)
            if (foreground) PlaybackLifecycle.playerActive = false
        }
    }
}
