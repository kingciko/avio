package com.azeyn.player.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.exoplayer.ExoPlayer

data class PlaybackItem(val title:String,val url:String,val subtitle:String?=null,val startPositionMs:Long=0L,val playlistId:String?=null)

class MediaPlayback(context:Context) {
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var playbackStatus by mutableStateOf("Bereit")
        private set

    val player:ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setSeekBackIncrementMs(10_000)
        setSeekForwardIncrementMs(10_000)
    }

    fun play(item:PlaybackItem) {
        if (!item.url.startsWith("http://", true) && !item.url.startsWith("https://", true)) {
            errorMessage = "Ungültige Stream-Adresse. Bitte Playlist-Eintrag prüfen."
            playbackStatus = "Fehler"
            return
        }
        errorMessage = null
        playbackStatus = "Verbinde …"
        isBuffering = true
        val media=MediaItem.Builder().setUri(item.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).setSubtitle(item.subtitle).build())
            .build()
        player.setMediaItem(media)
        player.prepare()
        if (item.startPositionMs > 0L) player.seekTo(item.startPositionMs)
        errorMessage = null
        player.playWhenReady=true
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isBuffering = false
                playbackStatus = "Fehler"
                errorMessage = when (error.errorCode) {
                    androidx.media3.common.PlaybackException.ERROR_CODE_NETWORK_CONNECTION_FAILED,
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "Netzwerkverbindung fehlgeschlagen. Bitte Verbindung und Playlist prüfen."
                    androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> "Live-Position nicht mehr verfügbar. Bitte erneut laden."
                    else -> error.localizedMessage ?: "Stream konnte nicht wiedergegeben werden."
                }
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                playbackStatus = when (playbackState) {
                    Player.STATE_BUFFERING -> "Lädt …"
                    Player.STATE_READY -> { errorMessage = null; "Wiedergabebereit" }
                    Player.STATE_ENDED -> "Beendet"
                    Player.STATE_IDLE -> "Bereit"
                    else -> playbackStatus
                }
            }
        })
    }

    fun retry(item: PlaybackItem) = play(item)

    fun release() { isBuffering = false; playbackStatus = "Beendet"; player.release() }
}
