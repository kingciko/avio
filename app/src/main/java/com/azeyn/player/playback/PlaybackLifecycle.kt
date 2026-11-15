package com.azeyn.player.playback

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
}

/**
 * Stops [player] when the app is no longer visible. Live TV is stopped (and
 * restarted when the app comes back), movies are paused at their position.
 */
@Composable
fun StopInBackground(player: Player, live: Boolean) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        PlaybackLifecycle.playerActive = true
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> if (live) player.stop() else player.pause()
                Lifecycle.Event.ON_START -> if (live && player.playbackState == Player.STATE_IDLE && player.currentMediaItem != null) {
                    player.prepare(); player.playWhenReady = true
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            PlaybackLifecycle.playerActive = false
        }
    }
}
